/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.config.values;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static combatant.client.config.values.ItemCooldownRulesValue.*;
import static org.junit.jupiter.api.Assertions.*;

class ItemCooldownRulesValueTest {
    private static final String A = "minecraft:golden_apple";
    private static final String B = "minecraft:totem_of_undying";
    private static final String C = "minecraft:apple";
    private static final Rule FIRST = new Rule(true, 30, 2, 12, Scope.PVP_GRACE,
            Trigger.CONSUME_FINISH, UseBlockMode.WINDOW);
    private static final Rule SECOND = new Rule(false, 60, 1, 0, Scope.ALWAYS,
            Trigger.TOTEM_POP, UseBlockMode.NONE);
    private static final Rule EDITED = new Rule(true, 3600, 64, 3600, Scope.PVP_ONLY,
            Trigger.INTERACT_ACCEPT, UseBlockMode.ANY);

    private static Map<String, Rule> defaults() {
        var defaults = new LinkedHashMap<String, Rule>();
        defaults.put(A, FIRST);
        defaults.put(B, SECOND);
        return defaults;
    }

    private static ItemCooldownRulesValue model() { return new ItemCooldownRulesValue("rules", defaults()); }

    @Test void constructorAndReadsDetachAllWritableCollections() {
        var supplied = defaults();
        var model = new ItemCooldownRulesValue("rules", supplied);
        var original = model.get();
        supplied.clear();
        assertEquals(0L, model.revision());
        assertSame(original, model.getRules());
        assertEquals(List.of(A, B), List.copyOf(original.keySet()));
        assertThrows(UnsupportedOperationException.class, () -> original.put(C, EDITED));
        assertThrows(UnsupportedOperationException.class, () -> original.entrySet().iterator().next().setValue(EDITED));
        model.getItemIds().clear();
        assertSame(original, model.get());
        assertEquals(List.of(A, B), List.copyOf(model.getItemIds()));
        model.putRule(A, EDITED);
        assertEquals(FIRST, original.get(A));
        assertEquals(EDITED, model.getRule(A));
        assertEquals(1L, model.revision());
    }

    @Test void strictReplacementPublishesEntireSnapshotOnceAndDetectsReorder() throws Exception {
        var model = model();
        var revisions = new ArrayList<Long>();
        var snapshots = new ArrayList<Map<String, Rule>>();
        try (var ignored = model.subscribe(rev -> { revisions.add(rev); snapshots.add(model.get()); })) {
            var proposal = new LinkedHashMap<String, Rule>();
            proposal.put(" TOTEM_OF_UNDYING ", EDITED);
            proposal.put("golden_apple", FIRST);
            var prepared = prepareRules(proposal);
            assertNotNull(prepared);
            assertEquals(List.of(B, A), List.copyOf(prepared.keySet()));
            assertEquals(0L, model.revision());
            assertThrows(UnsupportedOperationException.class, () -> prepared.clear());
            model.set(prepared);
            assertEquals(List.of(1L), revisions);
            assertSame(model.get(), snapshots.getFirst());
            assertEquals(EDITED, model.getRule(B));
            proposal.clear();
            var current = model.get();
            model.set(new LinkedHashMap<>(current));
            assertSame(current, model.get());
            assertEquals(1L, model.revision());
            var reordered = new LinkedHashMap<String, Rule>();
            reordered.put(A, FIRST);
            reordered.put(B, EDITED);
            model.set(reordered);
            assertEquals(List.of(1L, 2L), revisions);
            assertEquals(List.of(A, B), List.copyOf(model.get().keySet()));
            assertEquals(List.of(B, A), List.copyOf(current.keySet()));
        }
    }

    @Test void invalidWholeProposalsNeverPartiallyMutate() throws Exception {
        var model = model();
        var original = model.get();
        try (var ignored = model.subscribe(rev -> fail("Invalid proposal published"))) {
            var duplicates = new LinkedHashMap<String, Rule>();
            duplicates.put(A, FIRST);
            duplicates.put(" GOLDEN_APPLE ", SECOND);
            assertNull(prepareRules(duplicates));
            assertTrue(model.set(duplicates).isRejected());
            assertNull(prepareRules(Map.of("minecraft:bad id", FIRST)));
            assertNull(prepareRules(Map.of(C, new Rule(true, 3601, 1, 0,
                    Scope.ALWAYS, Trigger.CONSUME_FINISH, UseBlockMode.NONE))));
            assertNull(prepareRules(Map.of(C, new Rule(true, 1, 0, 0,
                    Scope.ALWAYS, Trigger.CONSUME_FINISH, UseBlockMode.NONE))));
            assertNull(prepareRules(Map.of(C, new Rule(true, 1, 1, -1,
                    Scope.ALWAYS, Trigger.CONSUME_FINISH, UseBlockMode.NONE))));
            assertNull(prepareRules(Map.of(C, new Rule(true, 1, 1, 0,
                    null, Trigger.CONSUME_FINISH, UseBlockMode.NONE))));
            assertNull(prepareRules(Map.of(C, new Rule(true, 1, 1, 0,
                    Scope.ALWAYS, null, UseBlockMode.NONE))));
            assertNull(prepareRules(Map.of(C, new Rule(true, 1, 1, 0,
                    Scope.ALWAYS, Trigger.CONSUME_FINISH, (UseBlockMode) null))));
            assertNull(prepareRules(Map.of(C, "not a rule")));
            assertTrue(model.set(null).isRejected());
            assertSame(original, model.get());
            assertEquals(0L, model.revision());
        }
    }

    @Test void membershipReplacementRetainsRulesAndUsesDefaultsForNewEntries() throws Exception {
        var model = model();
        model.putRule(B, EDITED);
        var seen = new ArrayList<Map<String, Rule>>();
        try (var ignored = model.subscribe(rev -> seen.add(model.get()))) {
            var selection = new LinkedHashSet<>(List.of(B, C));
            model.replaceItemIds(selection);
            assertEquals(1, seen.size());
            assertEquals(2L, model.revision());
            assertSame(model.get(), seen.getFirst());
            assertEquals(List.of(B, C), List.copyOf(model.get().keySet()));
            assertEquals(EDITED, model.getRule(B));
            assertEquals(model.getDefaultRule(C), model.getRule(C));
            assertFalse(model.containsRule(A));
            var current = model.get();
            model.replaceItemIds(selection);
            assertSame(current, model.get());
            model.replaceItemIds(new LinkedHashSet<>(List.of(A, B)));
            assertEquals(FIRST, model.getRule(A));
            assertEquals(EDITED, model.getRule(B));
            assertEquals(2, seen.size());
            model.replaceItemIds(Set.of());
            assertTrue(model.get().isEmpty());
            assertEquals(3, seen.size());
        }
    }

    @Test void nativeMembershipAndFieldWritesHaveStableNoOps() {
        var model = model();
        var original = model.get();
        assertSame(FIRST, model.ensureRule(A));
        model.putRule(A, FIRST);
        model.removeRule(C);
        assertSame(original, model.get());
        assertEquals(0L, model.revision());
        assertEquals(model.getDefaultRule(C), model.ensureRule(C));
        assertEquals(1L, model.revision());
        model.putRule(C, new Rule(true, 9999, 0, -5, null, null, (UseBlockMode) null));
        assertEquals(new Rule(true, 3600, 1, 0, Scope.PVP_GRACE,
                Trigger.CONSUME_FINISH, UseBlockMode.NONE), model.getRule(C));
        assertEquals(2L, model.revision());
        model.removeRule(C);
        assertEquals(3L, model.revision());
        var finalSnapshot = model.get();
        model.resetToDefaults();
        assertSame(finalSnapshot, model.get());
        assertEquals(3L, model.revision());
    }

    @Test void persistedMembershipAndOrderRoundTripWithoutResurrectingDefaults() throws Exception {
        var model = model();
        var proposal = new LinkedHashMap<String, Rule>();
        proposal.put(C, EDITED);
        proposal.put(A, FIRST);
        model.set(proposal);
        var restored = model();
        var snapshots = new ArrayList<Map<String, Rule>>();
        try (var ignored = restored.subscribe(rev -> snapshots.add(restored.get()))) {
            restored.fromJson(model.toJson());
            assertEquals(1, snapshots.size());
            assertEquals(1L, restored.revision());
            assertEquals(List.of(C, A), List.copyOf(restored.get().keySet()));
            assertEquals(model.get(), restored.get());
            assertFalse(restored.containsRule(B));
            var first = restored.get();
            restored.fromJson(model.toJson());
            assertSame(first, restored.get());
            model.set(Map.of());
            restored.fromJson(model.toJson());
            assertTrue(restored.get().isEmpty());
            assertEquals(2L, restored.revision());
            restored.resetToDefaults();
            assertEquals(defaults(), restored.get());
            assertEquals(3L, restored.revision());
        }
    }

    @Test void legacyPartialFieldsAndBlockUseStillLoadInOnePublication() {
        var model = model();
        var json = new LinkedHashMap<String, Object>();
        json.put("golden_apple", Map.of("seconds", "9999", "uses", 0));
        json.put("totem_of_undying", Map.of("block_use", "true", "scope", "PVP_ONLY"));
        model.fromJson(json);
        assertEquals(1L, model.revision());
        assertEquals(new Rule(true, 3600, 1, 12, Scope.PVP_GRACE,
                Trigger.CONSUME_FINISH, UseBlockMode.WINDOW), model.getRule(A));
        assertEquals(new Rule(false, 60, 1, 0, Scope.PVP_ONLY,
                Trigger.TOTEM_POP, UseBlockMode.COOLDOWN), model.getRule(B));
        model.fromJson("malformed");
        assertEquals(1L, model.revision());
        assertEquals(new Rule(true, 3600, 1, 12, Scope.PVP_GRACE,
                Trigger.CONSUME_FINISH, UseBlockMode.WINDOW), model.getRule(A));
    }

    @Test void requiredObserverFailureIsReportedAfterRuleMutation() {
        var model = model();
        model.subscribeRequired(rev -> {
            throw new IllegalStateException("observer down");
        });
        try {
            var result = model.putRule(C, EDITED);
            assertEquals(combatant.client.config.model.MutationResult.Outcome.FAILED, result.outcome());
            assertTrue(result.stateChanged());
            assertEquals("value.observer_failed", result.reason().code());
        } finally {
            combatant.client.runtime.error.ErrorHandler.unregister(model);
        }
    }
}
