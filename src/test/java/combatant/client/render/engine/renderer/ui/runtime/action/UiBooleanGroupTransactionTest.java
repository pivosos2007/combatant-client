/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.OptionGroupTestSupport;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.config.values.TargetFilterFlag;
import combatant.client.config.values.TargetFilterValue;
import combatant.client.config.values.BooleanValue;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static org.junit.jupiter.api.Assertions.*;

class UiBooleanGroupTransactionTest {
    private static Map<String, Boolean> pair(boolean a, boolean b) {
        var result = new LinkedHashMap<String, Boolean>();
        result.put("a", a);
        result.put("b", b);
        return result;
    }

    private static OwnerScope owner() {
        return new OwnerScope(UiBooleanGroupTransactionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static BooleanGroupValue group(String name, Map<String, Boolean> defaults) {
        return new BooleanGroupValue(name, defaults.entrySet().stream()
                .map(e -> BooleanGroupValue.Member.of(e.getKey(), e.getValue()))
                .toList());
    }

    @Test void allModelMutationPathsPublishWholeImmutableSnapshots() throws Exception {
        var defaults = pair(false, false);
        var model = group("options", defaults);
        defaults.put("a", true);
        var initial = OptionGroupTestSupport.selectedMap(model);
        assertEquals(pair(false, false), initial);
        assertThrows(UnsupportedOperationException.class, () -> model.get().states().clear());
        var seen = new ArrayList<Map<String, Boolean>>();
        try (var subscription = model.subscribe(rev -> seen.add(OptionGroupTestSupport.selectedMap(model)))) {
            var replacement = pair(true, true);
            assertEquals(combatant.client.config.model.MutationResult.Outcome.APPLIED,
                    OptionGroupTestSupport.apply(model, replacement).outcome());
            replacement.put("a", false);
            assertEquals(1, model.revision());
            assertEquals(List.of(pair(true, true)), seen);
            assertEquals(pair(false, false), initial);
            assertEquals(combatant.client.config.model.MutationResult.Outcome.UNCHANGED,
                    OptionGroupTestSupport.apply(model, pair(true, true)).outcome());
            assertEquals(combatant.client.config.model.MutationResult.Outcome.UNCHANGED,
                    OptionGroupTestSupport.set(model, "a", true).outcome());
            assertEquals(1, model.revision());
            assertTrue(OptionGroupTestSupport.set(model, "a", false).isApplied());
            assertEquals(2, model.revision());
            model.fromJson(Map.of("a", true, "b", false, "unknown", true));
            assertEquals(3, model.revision());
            assertEquals(List.of(pair(true, true), pair(false, true), pair(true, false)), seen);
            assertEquals(List.of("a", "b"), List.copyOf(OptionGroupTestSupport.selectedMap(model).keySet()));
        }
    }

    @Test void orderedMountedGroupCommitNotifiesOnlyAfterBothOptionsAreWritten() throws Exception {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.node("@component:5:Group:1:g:", UiNodeType.BUTTON, UiStyle.DEFAULT));
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var model = group("options", pair(false, false));
            var binding = UiSettingBinding.openBooleanGroup(component.owner(), model, () -> true, () -> true, key -> true);
            var sink = new AtomicReference<UiSettingEditCommand.Reply>();
            binding.registerMountedCommands(runtime.actions(), component, "edit", sink::set);
            var captured = runtime.actions().capture("@mounted.edit", node);
            long id = binding.readCommands().bindingId();
            var seen = new ArrayList<Map<String, Boolean>>();
            try (var subscription = model.subscribe(rev -> seen.add(OptionGroupTestSupport.selectedMap(model)))) {
                var begin = binding.dispatchMountedCommand(runtime.actions(), captured, node,
                        new UiSettingEditCommand.Begin(id, 1, 0));
                assertEquals(BEGUN, begin.result());
                assertEquals(1, begin.editId());
                var proposal = new LinkedHashMap<String, Boolean>();
                proposal.put("b", true);
                proposal.put("a", true);
                var command = new UiSettingEditCommand.BooleanGroup(proposal);
                proposal.put("a", false);
                var preview = binding.dispatchMountedCommand(runtime.actions(), captured, node,
                        new UiSettingEditCommand.Preview(id, 2, 1, command));
                assertEquals(PREVIEWED, preview.result());
                assertEquals(pair(false, false), OptionGroupTestSupport.selectedMap(model));
                assertEquals(pair(true, true), binding.read().display());
                assertEquals(List.of("a", "b"), List.copyOf(binding.read().display().keySet()));
                assertTrue(seen.isEmpty());
                var commit = new UiSettingEditCommand.Commit(id, 3, 1);
                assertEquals(COMMITTED, binding.dispatchMountedCommand(runtime.actions(), captured, node, commit).result());
                assertEquals(COMMITTED, sink.get().result());
                assertEquals(List.of(pair(true, true)), seen);
                assertEquals(1, model.revision());
                assertEquals(OUT_OF_ORDER, binding.execute(commit).result());
                assertEquals(1, model.revision());
            }
        } finally { runtime.releaseDocument(); }
    }

    @Test void atomicGroupApplyPublishesOnceAndRejectsStaleReplayOrActiveEdit() throws Exception {
        try (var scope = owner()) {
            var model = group("options", pair(false, false));
            var binding = UiSettingBinding.openBooleanGroup(scope, model, () -> true, () -> true, key -> true);
            long id = binding.readCommands().bindingId();
            var observed = new ArrayList<Map<String, Boolean>>();
            try (var sub = model.subscribe(rev -> observed.add(OptionGroupTestSupport.selectedMap(model)))) {
                var apply = new UiSettingEditCommand.Apply(id, 1, 0,
                        new UiSettingEditCommand.BooleanGroup(pair(true, true)));
                var receipt = binding.execute(apply);
                assertEquals(COMMITTED, receipt.result());
                assertEquals(1L, receipt.acceptedThrough());
                assertEquals(0L, receipt.editId());
                assertFalse(binding.read().editing());
                assertEquals(List.of(pair(true, true)), observed);
                assertEquals(OUT_OF_ORDER, binding.execute(apply).result());
                assertEquals(STALE, binding.execute(new UiSettingEditCommand.Apply(id, 2, 0,
                        new UiSettingEditCommand.BooleanGroup(pair(false, false)))).result());
                assertEquals(INVALID, binding.execute(new UiSettingEditCommand.Apply(id, 3, 1,
                        new UiSettingEditCommand.BooleanGroup(Map.of("a", false)))).result());
                assertEquals(BEGUN, binding.execute(new UiSettingEditCommand.Begin(id, 4, 1)).result());
                assertEquals(STALE, binding.execute(new UiSettingEditCommand.Apply(id, 5, 1,
                        new UiSettingEditCommand.BooleanGroup(pair(false, false)))).result());
                assertTrue(binding.read().editing());
                assertEquals(4L, binding.readCommands().editId());
                assertEquals(CANCELLED, binding.execute(new UiSettingEditCommand.Cancel(id, 6, 4)).result());
                assertEquals(1L, model.revision());
                assertEquals(List.of(pair(true, true)), observed);
            }
        }
    }

    @Test void atomicMountedWriteHonorsFinalAdmissionFence() throws Exception {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.node("@component:5:Group:1:g:", UiNodeType.BUTTON, UiStyle.DEFAULT));
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var model = group("options", pair(false, false));
            var binding = UiSettingBinding.openBooleanGroup(component.owner(), model, () -> true, () -> true, key -> true);
            var checks = new java.util.concurrent.atomic.AtomicInteger();
            var replies = new ArrayList<UiSettingEditCommand.Reply>();
            binding.registerMountedCommands(runtime.actions(), component, "edit", replies::add,
                    null, null, command -> checks.incrementAndGet() == 1);
            var capture = runtime.actions().capture("@mounted.edit", node);
            long id = binding.readCommands().bindingId();
            var command = new UiSettingEditCommand.Apply(id, 1, 0,
                    new UiSettingEditCommand.BooleanGroup(pair(true, true)));
            var receipt = binding.dispatchMountedCommand(runtime.actions(), capture, node, command);
            assertNotNull(receipt);
            assertEquals(CANCELLED, receipt.result());
            assertEquals(2, checks.get());
            assertEquals(1L, receipt.acceptedThrough());
            assertEquals(List.of(receipt), replies);
            assertEquals(pair(false, false), OptionGroupTestSupport.selectedMap(model));
            assertEquals(0L, model.revision());
            assertFalse(binding.read().editing());
        } finally { runtime.releaseDocument(); }
    }

    @Test void invalidShapeAndExternalMutationInvalidateTheDraft() {
        try (var scope = owner()) {
            var model = group("options", pair(false, false));
            var binding = UiSettingBinding.openBooleanGroup(scope, model, () -> true, () -> true, key -> true);
            long id = binding.readCommands().bindingId();
            assertEquals(BEGUN, binding.execute(new UiSettingEditCommand.Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new UiSettingEditCommand.Preview(id, 2, 1,
                    new UiSettingEditCommand.BooleanGroup(pair(true, true)))).result());
            assertEquals(INVALID, binding.execute(new UiSettingEditCommand.Preview(id, 3, 1,
                    new UiSettingEditCommand.BooleanGroup(Map.of("a", true, "unknown", true)))).result());
            assertEquals(NO_PREVIEW, binding.execute(new UiSettingEditCommand.Commit(id, 4, 1)).result());
            assertEquals(0, model.revision());
            var edit = binding.begin(0);
            var direct = pair(true, true);
            assertEquals(PREVIEWED, binding.preview(edit, direct));
            direct.put("a", false);
            assertEquals(pair(true, true), binding.read().display());
            model.fromJson(Map.of("b", true));
            assertEquals(STALE, binding.commit(edit));
            assertEquals(pair(false, true), OptionGroupTestSupport.selectedMap(model));
            assertEquals(1, model.revision());
        }
    }

    @Test void permissionRevocationWrongKindsAndSubclassSemanticsFailClosed() {
        try (var scope = owner()) {
            var model = group("options", pair(false, false));
            var writable = new AtomicBoolean(true);
            var binding = UiSettingBinding.openBooleanGroup(scope, model, () -> true, writable::get, key -> true);
            var edit = binding.begin(0);
            assertEquals(PREVIEWED, binding.preview(edit, pair(true, true)));
            writable.set(false);
            assertEquals(READ_ONLY, binding.commit(edit));
            assertEquals(0, model.revision());
            writable.set(true);
            model.setSensitive(true);
            assertNull(binding.readCommands());
            assertNull(binding.begin(0));
            var scalar = UiSettingBinding.open(scope, new BooleanValue("scalar", false), Boolean.class, () -> true, () -> true);
            long id = scalar.readCommands().bindingId();
            assertEquals(BEGUN, scalar.execute(new UiSettingEditCommand.Begin(id, 1, 0)).result());
            assertEquals(INVALID, scalar.execute(new UiSettingEditCommand.Preview(id, 2, 1,
                    new UiSettingEditCommand.BooleanGroup(pair(true, true)))).result());
            assertEquals(NO_PREVIEW, scalar.execute(new UiSettingEditCommand.Commit(id, 3, 1)).result());
            assertThrows(IllegalArgumentException.class, () -> UiSettingBinding.openBooleanGroup(scope,
                    new FlagSetValue<>("subclass", List.of(BooleanGroupValue.Member.of("a", false),
                            BooleanGroupValue.Member.of("b", false))) { }, () -> true, () -> true, key -> true));
            assertThrows(IllegalArgumentException.class, () -> new UiSettingEditCommand.BooleanGroup(Map.of("", true)));
        }
    }

    @Test void fixedTargetFiltersPublishTheSameEffectiveAndPersistedValues() throws Exception {
        var model = TargetFilterValue.builder("targets", true)
                .defaultTo(TargetFilterFlag.PLAYERS_ONLY, false)
                .defaultTo(TargetFilterFlag.MOBS_ONLY, true)
                .build();
        var effective = OptionGroupTestSupport.selectedMap(model);
        assertTrue(effective.get(TargetFilterFlag.PLAYERS_ONLY.settingId()));
        assertFalse(effective.get(TargetFilterFlag.MOBS_ONLY.settingId()));
        assertNotNull(model.option(TargetFilterFlag.PLAYERS_ONLY).disabledReason());
        assertNotNull(model.option(TargetFilterFlag.MOBS_ONLY).disabledReason());
        var seen = new ArrayList<Map<String, Boolean>>();
        try (var listener = model.subscribe(ignored -> seen.add(OptionGroupTestSupport.selectedMap(model)))) {
            model.set(TargetFilterFlag.PLAYERS_ONLY, false);
            model.set(TargetFilterFlag.MOBS_ONLY, true);
            assertEquals(0L, model.revision());
            var candidate = new LinkedHashMap<>(OptionGroupTestSupport.selectedMap(model));
            candidate.put(TargetFilterFlag.PLAYERS_ONLY.settingId(), false);
            candidate.put(TargetFilterFlag.MOBS_ONLY.settingId(), true);
            candidate.put(TargetFilterFlag.VISIBLE_ONLY.settingId(), true);
            assertEquals(combatant.client.config.model.MutationResult.Outcome.PROHIBITED,
                    OptionGroupTestSupport.apply(model, candidate).outcome());
            assertEquals(0L, model.revision());
            candidate.put(TargetFilterFlag.PLAYERS_ONLY.settingId(), true);
            candidate.put(TargetFilterFlag.MOBS_ONLY.settingId(), false);
            assertTrue(OptionGroupTestSupport.apply(model, candidate).isApplied());
            assertEquals(1L, model.revision());
            assertEquals(List.of(OptionGroupTestSupport.selectedMap(model)), seen);
            assertTrue(model.get(TargetFilterFlag.VISIBLE_ONLY));
            assertTrue(model.get(TargetFilterFlag.PLAYERS_ONLY));
            assertFalse(model.get(TargetFilterFlag.MOBS_ONLY));
            assertTrue(model.configured(TargetFilterFlag.VISIBLE_ONLY));
            model.fromJson(Map.of(TargetFilterFlag.PLAYERS_ONLY.settingId(), false, TargetFilterFlag.MOBS_ONLY.settingId(), true));
            assertEquals(2L, model.revision());
            assertTrue(model.get(TargetFilterFlag.PLAYERS_ONLY));
            assertFalse(model.get(TargetFilterFlag.MOBS_ONLY));
            assertFalse(model.configured(TargetFilterFlag.PLAYERS_ONLY));
            assertTrue(model.configured(TargetFilterFlag.MOBS_ONLY));
            assertFalse(model.get(TargetFilterFlag.VISIBLE_ONLY));
            assertEquals(2, seen.size());
        }
    }

    @Test void fixedTargetFilterProposalCannotPartiallyCommit() {
        try (var scope = owner()) {
            var model = new TargetFilterValue("targets", true);
            var binding = UiSettingBinding.openBooleanGroup(scope, model, () -> true, () -> true, key -> true);
            long id = binding.readCommands().bindingId();
            var candidate = new LinkedHashMap<>(OptionGroupTestSupport.selectedMap(model));
            candidate.put(TargetFilterFlag.PLAYERS_ONLY.settingId(), false);
            candidate.put(TargetFilterFlag.VISIBLE_ONLY.settingId(), true);
            assertEquals(READ_ONLY, binding.execute(new UiSettingEditCommand.Apply(id, 1, 0,
                    new UiSettingEditCommand.BooleanGroup(candidate))).result());
            assertEquals(0L, model.revision());
            assertFalse(model.get(TargetFilterFlag.VISIBLE_ONLY));
            candidate.put(TargetFilterFlag.PLAYERS_ONLY.settingId(), true);
            assertEquals(COMMITTED, binding.execute(new UiSettingEditCommand.Apply(id, 2, 0,
                    new UiSettingEditCommand.BooleanGroup(candidate))).result());
            assertTrue(model.get(TargetFilterFlag.VISIBLE_ONLY));
            assertEquals(1L, model.revision());
        }
    }

    @Test void changedOptionPolicyIsRecheckedBeforeCommitAndUnchangedKeysNeedNoWritePermission() {
        try (var scope = owner()) {
            var model = group("options", pair(false, false));
            var allowB = new AtomicBoolean(true);
            var binding = UiSettingBinding.openBooleanGroup(scope, model, () -> true, () -> true,
                    key -> !"b".equals(key) || allowB.get());
            var edit = binding.begin(0L);
            assertEquals(PREVIEWED, binding.preview(edit, pair(true, true)));
            allowB.set(false);
            assertEquals(READ_ONLY, binding.commit(edit));
            assertEquals(pair(false, false), OptionGroupTestSupport.selectedMap(model));
            assertEquals(0L, model.revision());
            assertFalse(binding.read().editing());
            long id = binding.readCommands().bindingId();
            assertEquals(READ_ONLY, binding.execute(new UiSettingEditCommand.Apply(id, 1, 0,
                    new UiSettingEditCommand.BooleanGroup(pair(true, true)))).result());
            assertEquals(COMMITTED, binding.execute(new UiSettingEditCommand.Apply(id, 2, 0,
                    new UiSettingEditCommand.BooleanGroup(pair(true, false)))).result());
            assertEquals(pair(true, false), OptionGroupTestSupport.selectedMap(model));
            assertEquals(1L, model.revision());
        }
    }

    @Test void reentrantModelChangeDuringOptionCheckRejectsOldProposal() {
        try (var scope = owner()) {
            var model = group("options", pair(false, false));
            var binding = UiSettingBinding.openBooleanGroup(scope, model, () -> true, () -> true, key -> {
                OptionGroupTestSupport.set(model, "b", true);
                return true;
            });
            long id = binding.readCommands().bindingId();
            assertEquals(STALE, binding.execute(new UiSettingEditCommand.Apply(id, 1, 0,
                    new UiSettingEditCommand.BooleanGroup(pair(true, false)))).result());
            assertEquals(pair(false, true), OptionGroupTestSupport.selectedMap(model));
            assertEquals(1L, model.revision());
        }
    }

}
