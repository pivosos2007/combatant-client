/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;
import combatant.client.config.model.Restriction;
import combatant.client.config.model.SettingFailure;
import combatant.client.config.model.SettingStatus;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SelectionContractTest {

    @Test
    void flagSetBulkSetReturnsProhibitedAndGetIsUnmodifiable() {
        TargetFilterValue filters = new TargetFilterValue("targets", true);

        assertThrows(UnsupportedOperationException.class, () -> filters.get().states().clear());
        assertFalse(filters.option(TargetFilterFlag.PLAYERS_ONLY).writable());

        // Single-member edit of fixed PLAYERS_ONLY is PROHIBITED
        MutationResult single = filters.set(TargetFilterFlag.PLAYERS_ONLY, false);
        assertEquals(MutationResult.Outcome.PROHIBITED, single.outcome());

        // Group mutation must return the same PROHIBITED outcome (not INVALID) and leave state untouched
        MutationResult bulk = filters.applySelection(List.of(
                new OptionGroupValue.OptionChange(filters.option(TargetFilterFlag.PLAYERS_ONLY), false)));
        assertEquals(MutationResult.Outcome.PROHIBITED, bulk.outcome());
        assertEquals(single.reason(), bulk.reason());
        assertTrue(filters.get(TargetFilterFlag.PLAYERS_ONLY));
        ConfigValue<TargetFilterValue.Snapshot> model = filters;
        long revision = model.revision();
        java.util.EnumSet<TargetFilterFlag> bad = java.util.EnumSet.noneOf(TargetFilterFlag.class);
        for (TargetFilterFlag flag : TargetFilterFlag.values()) {
            if (filters.configured(flag)) bad.add(flag);
        }
        bad.remove(TargetFilterFlag.PLAYERS_ONLY);
        MutationResult bulkSnapshot = model.mutate(new TargetFilterValue.Snapshot(bad, true));
        assertEquals(MutationResult.Outcome.PROHIBITED, bulkSnapshot.outcome());
        assertEquals(single.reason(), bulkSnapshot.reason());
        assertTrue(filters.configured(TargetFilterFlag.PLAYERS_ONLY));
        assertEquals(revision, model.revision());

        // Unknown/foreign interactive member handle is rejected
        TargetFilterValue other = new TargetFilterValue("other", false);
        MutationResult foreign = filters.applySelection(List.of(
                new OptionGroupValue.OptionChange(other.option(TargetFilterFlag.VISIBLE_ONLY), true)));
        assertEquals(MutationResult.Outcome.INVALID, foreign.outcome());
        assertEquals(revision, model.revision());

        java.util.EnumSet<TargetFilterFlag> next = java.util.EnumSet.noneOf(TargetFilterFlag.class);
        for (TargetFilterFlag flag : TargetFilterFlag.values()) {
            if (filters.configured(flag)) next.add(flag);
        }
        next.add(TargetFilterFlag.VISIBLE_ONLY);
        assertEquals(MutationResult.Outcome.APPLIED, model.mutate(new TargetFilterValue.Snapshot(next, true)).outcome());
        assertTrue(filters.configured(TargetFilterFlag.VISIBLE_ONLY));
        assertEquals(revision + 1, model.revision());
    }

    @Test
    void modeValueRejectsUnavailableInteractiveIdsEvenWhenDynamicListIsEmptyOrThrows() {
        AtomicReference<List<String>> options = new AtomicReference<>(List.of());
        AtomicBoolean explode = new AtomicBoolean(false);
        ModeValue mode = new ModeValue("theme", "dark", () -> {
            if (explode.get()) throw new IllegalStateException("provider down");
            return options.get();
        }, s -> s);
        try {
            // Empty dynamic list -> interactive set must reject (not soft-pass!)
            MutationResult emptyReject = mode.set("light");
            assertEquals(MutationResult.Outcome.PROHIBITED, emptyReject.outcome());
            assertEquals("dark", mode.get());
            assertEquals(MutationResult.Outcome.PROHIBITED, mode.next().outcome());

            // Throwing dynamic provider -> FAILED with incident, never an apparently empty option list.
            explode.set(true);
            MutationResult nextFailed = mode.next();
            assertEquals(MutationResult.Outcome.FAILED, nextFailed.outcome());
            assertNotNull(nextFailed.incidentId());
            ErrorHandler.unregister(mode);
            MutationResult failed = mode.set("light");
            assertEquals(MutationResult.Outcome.FAILED, failed.outcome());
            assertEquals("dark", mode.get());
            assertNotNull(failed.incidentId());
            ErrorHandler.unregister(mode);

            // Once option becomes available, interactive set succeeds
            explode.set(false);
            options.set(List.of("dark", "light"));
            assertEquals(MutationResult.Outcome.APPLIED, mode.set("light").outcome());
            assertEquals("light", mode.get());
            assertEquals(MutationResult.Outcome.APPLIED, mode.next().outcome());
            assertEquals("dark", mode.get());
        } finally {
            ErrorHandler.unregister(mode);
        }
    }

    @Test
    void flagSetRejectsInvalidDeclarationsAndTracksConfiguredIntentSeparately() {
        BooleanGroupValue.Member a = BooleanGroupValue.Member.of("a", true);
        BooleanGroupValue group = new BooleanGroupValue("flags", List.of(a));
        assertEquals(MutationResult.Outcome.INVALID, group.set(BooleanGroupValue.Member.of("a", false), false).outcome());
        assertTrue(group.configured(a));
        assertThrows(IllegalArgumentException.class,
                () -> new BooleanGroupValue("dup", List.of(a, BooleanGroupValue.Member.of("a", false))));
        assertThrows(IllegalArgumentException.class,
                () -> new BooleanGroupValue("blank", List.of(BooleanGroupValue.Member.of(" ", true))));
        assertThrows(IllegalArgumentException.class,
                () -> new BooleanGroupValue("null", java.util.Arrays.asList(a, null)));
        assertThrows(NullPointerException.class,
                () -> TargetFilterValue.builder("override", false).defaultTo(null, true));

        TargetFilterValue fixed = TargetFilterValue.builder("fixed", true)
                .defaultTo(TargetFilterFlag.PLAYERS_ONLY, false)
                .build();
        assertFalse(fixed.configured(TargetFilterFlag.PLAYERS_ONLY));
        assertTrue(fixed.get(TargetFilterFlag.PLAYERS_ONLY));
        assertEquals(MutationResult.Outcome.APPLIED, fixed.set(TargetFilterFlag.PLAYERS_ONLY, true).outcome());
        assertTrue(fixed.configured(TargetFilterFlag.PLAYERS_ONLY));
    }

    @Test
    void modeValueValidatesStaticDeclarationsAndNeverPublishesUnavailableSelectionAsSelectable() {
        assertThrows(IllegalArgumentException.class, () -> new ModeValue("empty", "x"));
        assertThrows(IllegalArgumentException.class, () -> new ModeValue("bad_default", "missing", "dark", "light"));
        assertThrows(IllegalArgumentException.class, () -> new ModeValue("dup", "dark", "dark", "dark"));
        assertThrows(IllegalArgumentException.class, () -> new ModeValue("blank", "dark", "dark", " "));

        ModeValue fixed = new ModeValue("fixed", "dark", "dark", "light");
        assertEquals(MutationResult.Outcome.INVALID, fixed.set("missing").outcome());
        assertEquals(MutationResult.Outcome.INVALID, fixed.mutate("missing").outcome());
        assertEquals(MutationResult.Outcome.APPLIED, fixed.mutate("light").outcome());

        AtomicReference<List<String>> available = new AtomicReference<>(List.of("dark"));
        ModeValue dynamic = new ModeValue("dynamic", "dark", available::get, s -> s);
        try {
            LoadResult preserved = dynamic.fromJson("saved");
            assertEquals(LoadResult.Status.PRESERVED_INTENT, preserved.status());
            assertTrue(preserved.changed());
            assertEquals("saved", dynamic.selectedId());
            assertEquals(List.of("dark"), dynamic.getOptions());
            assertFalse(dynamic.getOptions().contains("saved"));
            assertEquals(List.of("dark"), dynamic.options().stream().map(Selection.Option::id).toList());
            assertEquals(MutationResult.Outcome.PROHIBITED, dynamic.mutate("other").outcome());
            assertEquals("saved", dynamic.selectedId());

            available.set(List.of("dark", "light"));
            assertEquals(MutationResult.Outcome.APPLIED, dynamic.mutate("light").outcome());
            assertEquals("light", dynamic.selectedId());
        } finally {
            ErrorHandler.unregister(dynamic);
        }
    }

    @Test
    void explicitSelectionOfCurrentExternalValueReplacesUnavailableIntent() {
        AtomicReference<String> external = new AtomicReference<>("alpha");
        ProviderSelectionValue<String> selection = new ProviderSelectionValue<>(
                "profile", external::get, external::set, () -> List.of("alpha"), s -> s, s -> s);
        AtomicReference<Object> published = new AtomicReference<>();
        selection.subscribe(rev -> published.set(selection.toJson()));

        assertEquals(LoadResult.Status.PRESERVED_INTENT, selection.fromJson("saved").status());
        assertEquals("saved", published.get());
        assertFalse(selection.refreshFromExternal());
        assertEquals("saved", selection.toJson());
        assertEquals(MutationResult.Outcome.APPLIED, selection.select("alpha").outcome());
        assertEquals("alpha", selection.toJson());
        assertEquals("alpha", published.get());
        assertEquals(MutationResult.Outcome.UNCHANGED, selection.select("alpha").outcome());

        selection.fromJson("saved");
        assertEquals(LoadResult.Status.APPLIED, selection.fromJson("alpha").status());
        assertEquals("alpha", selection.toJson());
    }

    @Test
    void providerSelectionPreservesConfiguredIntentAndTreatsProviderFailureAsFailure() {
        AtomicReference<List<String>> available = new AtomicReference<>(List.of("alpha", "beta"));
        AtomicReference<String> external = new AtomicReference<>("alpha");
        AtomicBoolean explode = new AtomicBoolean(false);
        ProviderSelectionValue<String> selection = new ProviderSelectionValue<>(
                "profile", external::get, external::set,
                () -> {
                    if (explode.get()) throw new IllegalStateException("provider down");
                    return available.get();
                },
                s -> s, s -> s);
        try {
            LoadResult preserved = selection.fromJson("saved");
            assertEquals(LoadResult.Status.PRESERVED_INTENT, preserved.status());
            assertTrue(preserved.changed());
            assertEquals("saved", selection.toJson());
            assertEquals("alpha", selection.get());
            assertEquals(List.of("alpha", "beta"),
                    selection.options().stream().map(Selection.Option::id).toList());

            assertEquals(MutationResult.Outcome.PROHIBITED, selection.mutate("gamma").outcome());
            assertEquals("alpha", external.get());

            explode.set(true);
            MutationResult failed = selection.mutate("beta");
            assertEquals(MutationResult.Outcome.FAILED, failed.outcome());
            assertEquals("saved", selection.toJson());
        } finally {
            ErrorHandler.unregister(selection);
        }

        ProviderSelectionValue<String> healthy = new ProviderSelectionValue<>(
                "profile2", external::get, external::set, available::get, s -> s, s -> s);
        try {
            assertEquals(MutationResult.Outcome.APPLIED, healthy.mutate("beta").outcome());
            assertEquals("beta", healthy.toJson());
        } finally {
            ErrorHandler.unregister(healthy);
        }
    }

    @Test
    void enumValueRejectsInvalidDeclarationsAndAmbiguousAliases() {
        assertThrows(IllegalArgumentException.class,
                () -> new EnumValue<TestEnum>("empty", TestEnum.A));
        assertThrows(IllegalArgumentException.class,
                () -> new EnumValue<>("default", null, TestEnum.A, TestEnum.B));
        assertThrows(IllegalArgumentException.class,
                () -> new EnumValue<>("dup", TestEnum.A, TestEnum.A, TestEnum.A));
        assertThrows(IllegalArgumentException.class,
                () -> new EnumValue<>("alias", AliasCollisionEnum.A,
                        AliasCollisionEnum.A, AliasCollisionEnum.B));
        assertThrows(IllegalArgumentException.class,
                () -> new EnumValue<>("other", TestEnum.C, TestEnum.A, TestEnum.B));

        EnumValue<TestEnum> value = new EnumValue<>("ok", TestEnum.A, TestEnum.A, TestEnum.B);
        assertEquals(MutationResult.Outcome.APPLIED, value.setById("b").outcome());
        assertEquals(TestEnum.B, value.get());
    }

    @Test
    void modeValueRecoveryProbesDynamicProviderInsteadOfSerialization() {
        AtomicBoolean explode = new AtomicBoolean(true);
        AtomicReference<List<String>> available = new AtomicReference<>(List.of("dark"));
        ModeValue mode = new ModeValue("recover_mode", "dark", () -> {
            if (explode.get()) throw new IllegalStateException("provider down");
            return available.get();
        }, s -> s);
        try {
            assertEquals(MutationResult.Outcome.FAILED, mode.set("light").outcome());
            assertFalse(SettingFailure.retry(mode));
            assertEquals(SettingStatus.Health.QUARANTINED, SettingFailure.health(mode));

            explode.set(false);
            available.set(List.of("dark", "light"));
            assertTrue(SettingFailure.retry(mode));
            assertEquals(SettingStatus.Health.OPERATIONAL, SettingFailure.health(mode));
        } finally {
            ErrorHandler.unregister(mode);
        }
    }

    @Test
    void providerSelectionRecoveryReappliesFailedExternalWrite() {
        AtomicReference<String> external = new AtomicReference<>("alpha");
        AtomicBoolean failApply = new AtomicBoolean(true);
        ProviderSelectionValue<String> selection = new ProviderSelectionValue<>(
                "profile_recover", external::get,
                next -> {
                    if (failApply.get()) throw new IllegalStateException("applier down");
                    external.set(next);
                },
                () -> List.of("alpha", "beta"), s -> s, s -> s);
        try {
            selection.fromJson("unavailable");
            assertEquals(MutationResult.Outcome.FAILED, selection.set("beta").outcome());
            assertEquals("alpha", external.get());
            assertEquals("unavailable", selection.toJson());
            assertFalse(SettingFailure.retry(selection));
            assertEquals("alpha", external.get());

            failApply.set(false);
            assertTrue(SettingFailure.retry(selection));
            assertEquals("beta", external.get());
            assertEquals("beta", selection.toJson());
        } finally {
            ErrorHandler.unregister(selection);
        }
    }

    @Test
    void requiredObserverRecoveryRerunsObserverBeforeClearingIncident() {
        AtomicBoolean broken = new AtomicBoolean(true);
        StringValue value = new StringValue("obs_recover", "a");
        value.subscribeRequired(rev -> {
            if (broken.get()) throw new IllegalStateException("observer down");
        });
        try {
            MutationResult failed = value.set("b");
            assertEquals(MutationResult.Outcome.FAILED, failed.outcome());
            assertFalse(SettingFailure.retry(value));
            assertEquals(SettingStatus.Health.QUARANTINED, SettingFailure.health(value));

            broken.set(false);
            assertTrue(SettingFailure.retry(value));
            assertEquals(SettingStatus.Health.OPERATIONAL, SettingFailure.health(value));
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void preservedIntentLoadRespectsDisposedAndUnhealthyBoundaries() {
        ModeValue disposed = new ModeValue("disposed_mode", "saved", () -> List.of("dark"), s -> s);
        disposed.dispose();
        LoadResult afterDispose = disposed.fromJson("saved");
        assertEquals(LoadResult.Status.FAILED, afterDispose.status());
        assertEquals("value.disposed", afterDispose.reason().code());

        ModeValue unhealthy = new ModeValue("unhealthy_mode", "saved", () -> List.of("dark"), s -> s);
        try {
            SettingFailure.report(unhealthy, "options", new IllegalStateException("boom"));
            LoadResult blocked = unhealthy.fromJson("saved");
            assertEquals(LoadResult.Status.FAILED, blocked.status());
            assertEquals("value.unhealthy", blocked.reason().code());
        } finally {
            ErrorHandler.unregister(unhealthy);
        }
    }

    private enum TestEnum { A, B, C }

    private enum AliasCollisionEnum implements EnumValue.AliasProvider {
        A, B;

        @Override
        public List<String> aliases() {
            return this == B ? List.of("a") : List.of();
        }
    }

    @Test
    void providerSelectionValueLeavesStateUnchangedWhenApplierThrowsOrOptionMissing() {
        AtomicReference<List<String>> available = new AtomicReference<>(List.of("alpha", "beta"));
        AtomicReference<String> external = new AtomicReference<>("alpha");
        AtomicBoolean failApply = new AtomicBoolean(false);

        ProviderSelectionValue<String> selection = new ProviderSelectionValue<>(
                "profile",
                external::get,
                next -> {
                    if (failApply.get()) throw new IllegalStateException("apply rejected");
                    external.set(next);
                },
                available::get,
                s -> s,
                s -> s
        );

        try {
            // Missing option -> rejected, state unchanged
            MutationResult missing = selection.set("gamma");
            assertEquals(MutationResult.Outcome.PROHIBITED, missing.outcome());
            assertEquals("alpha", selection.get());

            // Throwing applier -> FAILED, external & internal state unchanged, stateChanged == false
            failApply.set(true);
            MutationResult failed = selection.set("beta");
            assertEquals(MutationResult.Outcome.FAILED, failed.outcome());
            assertFalse(failed.stateChanged());
            assertEquals("alpha", external.get());
            assertEquals("alpha", selection.get());
            ErrorHandler.unregister(selection);

            // Healthy applier -> APPLIED
            failApply.set(false);
            assertEquals(MutationResult.Outcome.APPLIED, selection.set("beta").outcome());
            assertEquals("beta", external.get());
            assertEquals("beta", selection.get());
        } finally {
            ErrorHandler.unregister(selection);
        }
    }

    @Test
    void flagSetUnknownKeyIsNotWritableAndForeignMemberReasonOrderIsConsistent() {
        TargetFilterValue filters = new TargetFilterValue("targets", true);
        assertFalse(filters.option(TargetFilterFlag.PLAYERS_ONLY).writable());
        assertFalse(filters.option(TargetFilterFlag.MOBS_ONLY).writable());
        assertTrue(filters.option(TargetFilterFlag.VISIBLE_ONLY).writable());

        TargetFilterValue foreign = new TargetFilterValue("foreign", false);
        MutationResult res = filters.applySelection(List.of(
                new OptionGroupValue.OptionChange(foreign.option(TargetFilterFlag.VISIBLE_ONLY), true)));
        assertEquals(MutationResult.Outcome.INVALID, res.outcome());
        assertEquals("value.invalid_member", res.reason().code());
        assertEquals(List.of("targets", TargetFilterFlag.VISIBLE_ONLY.settingId()), res.reason().args());

        LoadResult unknown = filters.fromJson(Map.of("nonexistent_flag", true));
        assertEquals(LoadResult.Status.UNCHANGED, unknown.status());
        assertFalse(filters.configured(TargetFilterFlag.VISIBLE_ONLY));
        LoadResult malformed = filters.fromJson(Map.of("visible_only", "yes"));
        assertEquals(LoadResult.Status.INVALID, malformed.status());
        assertEquals("value.invalid_member", malformed.reason().code());
        assertEquals(List.of("targets", "visible_only"), malformed.reason().args());
    }

    @Test
    void modeValueOptionMutationsEnforceEditGateAndNextReturnsMutationResult() throws Exception {
        ModeValue mode = new ModeValue("cycle", "a", "a", "b");
        assertEquals(MutationResult.Outcome.APPLIED, mode.next().outcome());
        assertEquals("b", mode.get());

        // Off-thread addOption/removeOption throws IllegalStateException
        AtomicReference<Throwable> offThreadError = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                mode.addOption("c");
            } catch (Throwable t) {
                offThreadError.set(t);
            }
        });
        worker.start();
        worker.join();
        assertTrue(offThreadError.get() instanceof IllegalStateException);

        // Restricted / disposed blocks addOption, removeOption, and next()
        mode.dispose();
        assertFalse(mode.addOption("c"));
        assertFalse(mode.removeOption("a"));
        assertEquals(MutationResult.Outcome.PROHIBITED, mode.next().outcome());
    }

    @Test
    void providerSelectionSelectEnforcesEditGateAndTracksExternalChanges() {
        AtomicReference<List<String>> available = new AtomicReference<>(List.of("alpha", "beta"));
        AtomicReference<String> external = new AtomicReference<>("alpha");
        AtomicBoolean providerCalled = new AtomicBoolean(false);
        ProviderSelectionValue<String> selection = new ProviderSelectionValue<>(
                "ext_sel", external::get, external::set,
                () -> {
                    providerCalled.set(true);
                    return available.get();
                },
                s -> s, s -> s);
        try {
            // select() aligns with set() -> PROHIBITED for unavailable option
            MutationResult unavailable = selection.select("gamma");
            assertEquals(MutationResult.Outcome.PROHIBITED, unavailable.outcome());
            assertEquals("value.option_unavailable", unavailable.reason().code());

            // External state changes without going through selection -> toJson() reflects live external value
            external.set("beta");
            assertEquals("beta", selection.toJson());
            AtomicBoolean notified = new AtomicBoolean(false);
            selection.subscribe(rev -> notified.set(true));
            assertTrue(selection.refreshFromExternal());
            assertTrue(notified.get());
            assertFalse(selection.refreshFromExternal());

            // Disposed selection rejects select() before calling provider
            selection.dispose();
            providerCalled.set(false);
            MutationResult afterDispose = selection.select("alpha");
            assertEquals(MutationResult.Outcome.PROHIBITED, afterDispose.outcome());
            assertEquals("value.disposed", afterDispose.reason().code());
            assertFalse(providerCalled.get());
        } finally {
            ErrorHandler.unregister(selection);
        }
    }

    @Test
    void configValueWriteFailureReportsStateChangedAccurately() {
        ConfigValue<String> failsBeforeMutate = new ConfigValue<>("before", "init") {
            @Override
            protected void writeValue(String next) {
                throw new IllegalStateException("fail before mutate");
            }

            @Override
            public Object toJson() {
                return get();
            }

            @Override
            public LoadResult fromJson(Object json) {
                return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
            }
        };
        ConfigValue<String> failsAfterMutate = new ConfigValue<>("after", "init") {
            @Override
            protected void writeValue(String next) {
                super.writeValue(next);
                throw new IllegalStateException("fail after mutate");
            }

            @Override
            public Object toJson() {
                return get();
            }

            @Override
            public LoadResult fromJson(Object json) {
                return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
            }
        };
        try {
            MutationResult mBefore = failsBeforeMutate.mutate("next");
            assertEquals(MutationResult.Outcome.FAILED, mBefore.outcome());
            assertFalse(mBefore.stateChanged());
            ErrorHandler.unregister(failsBeforeMutate);

            LoadResult lBefore = failsBeforeMutate.fromJson("next");
            assertEquals(LoadResult.Status.FAILED, lBefore.status());
            assertFalse(lBefore.changed());

            MutationResult mAfter = failsAfterMutate.mutate("next");
            assertEquals(MutationResult.Outcome.FAILED, mAfter.outcome());
            assertTrue(mAfter.stateChanged());
            ErrorHandler.unregister(failsAfterMutate);

            LoadResult lAfter = failsAfterMutate.fromJson("third");
            assertEquals(LoadResult.Status.FAILED, lAfter.status());
            assertTrue(lAfter.changed());
        } finally {
            ErrorHandler.unregister(failsBeforeMutate);
            ErrorHandler.unregister(failsAfterMutate);
        }
    }

    @Test
    void optionRestrictionsDisableChoicesAndRejectWritesBeforeMutation() {
        Reason blockedReason = Reason.of("value.option_unavailable", "mode_opts", "b");
        Restriction blocked = Restriction.when("option_locked", () -> true, blockedReason);

        ModeValue mode = new ModeValue("mode_opts", "a", "a", "b");
        try {
            mode.restrictOption("b", blocked);
            assertTrue(mode.options().get(0).editable());
            assertEquals("a", mode.options().get(0).value());
            Selection.Option<String> disabled = mode.options().stream().filter(o -> o.id().equals("b")).findFirst().orElseThrow();
            assertFalse(disabled.editable());
            assertEquals("b", disabled.value());
            assertEquals(blockedReason, disabled.refusalReason());
            MutationResult selected = mode.select("b");
            assertEquals(MutationResult.Outcome.PROHIBITED, selected.outcome());
            assertEquals(blockedReason, selected.reason());
            assertEquals("a", mode.get());
            assertEquals(0L, mode.revision());
            assertEquals(MutationResult.Outcome.PROHIBITED, mode.next().outcome());
            assertEquals("a", mode.get());
            assertThrows(IllegalArgumentException.class, () -> mode.restrictOption("missing", blocked));
        } finally {
            ErrorHandler.unregister(mode);
        }

        EnumValue<TestEnum> enumValue = new EnumValue<>("enum_opts", TestEnum.A, TestEnum.A, TestEnum.B);
        try {
            enumValue.restrictOption("B", blocked);
            Selection.Option<TestEnum> disabled = enumValue.options().stream().filter(o -> o.id().equals("b")).findFirst().orElseThrow();
            assertFalse(disabled.editable());
            assertEquals(TestEnum.B, disabled.value());
            assertEquals(blockedReason, disabled.refusalReason());
            assertEquals(MutationResult.Outcome.PROHIBITED, enumValue.select("b").outcome());
            assertEquals(TestEnum.A, enumValue.get());
            assertThrows(IllegalArgumentException.class, () -> enumValue.restrictOption("c", blocked));
        } finally {
            ErrorHandler.unregister(enumValue);
        }

        AtomicReference<String> external = new AtomicReference<>("alpha");
        ProviderSelectionValue<String> selection = new ProviderSelectionValue<>(
                "provider_opts", external::get, external::set,
                () -> List.of("alpha", "beta"), s -> s, s -> "Label " + s);
        try {
            selection.restrictOption("beta", blocked);
            Selection.Option<String> disabled = selection.options().stream()
                    .filter(o -> o.id().equals("beta")).findFirst().orElseThrow();
            assertFalse(disabled.editable());
            assertEquals("beta", disabled.value());
            assertEquals("Label beta", disabled.label());
            assertEquals(blockedReason, disabled.refusalReason());
            assertEquals(MutationResult.Outcome.PROHIBITED, selection.select("beta").outcome());
            assertEquals("alpha", external.get());
        } finally {
            ErrorHandler.unregister(selection);
        }

        ModeValue broken = new ModeValue("broken_opts", "a", "a", "b")
                .restrictOption("b", Restriction.supplied("probe", () -> {
                    throw new IllegalStateException("option predicate down");
                }));
        try {
            MutationResult refused = broken.set("b");
            assertEquals(MutationResult.Outcome.PROHIBITED, refused.outcome());
            assertEquals("value.restriction_failed", refused.reason().code());
            assertFalse(String.valueOf(refused.reason().args().get(1)).isBlank());
            assertEquals("a", broken.get());
        } finally {
            ErrorHandler.unregister(broken);
        }
    }

    @Test
    void selectionOptionsExposeTypedValuesAndFailClosedVisibility() {
        ModeValue mode = new ModeValue("visible_mode", "a", "a", "b");
        AtomicBoolean showB = new AtomicBoolean(false);
        try {
            mode.optionVisibleWhen("b", showB::get);
            assertEquals("a", mode.options().get(0).value());
            assertTrue(mode.options().get(0).visible());
            assertFalse(mode.options().get(1).visible());
            assertEquals(List.of("a"), mode.options().stream()
                    .filter(Selection.Option::visible).map(Selection.Option::id).toList());

            // Hiding controls presentation only; an editable option remains selectable by code.
            assertEquals(MutationResult.Outcome.APPLIED, mode.select("b").outcome());
            assertEquals("b", mode.get());
            showB.set(true);
            assertTrue(mode.options().get(1).visible());
            assertThrows(IllegalArgumentException.class, () -> mode.optionVisibleWhen("missing", () -> true));
        } finally {
            ErrorHandler.unregister(mode);
        }

        EnumValue<TestEnum> enumValue = new EnumValue<>("visible_enum", TestEnum.A, TestEnum.A, TestEnum.B);
        try {
            enumValue.optionVisibleWhen("B", () -> false);
            Selection.Option<TestEnum> hidden = enumValue.options().stream()
                    .filter(o -> o.id().equals("b")).findFirst().orElseThrow();
            assertFalse(hidden.visible());
            assertTrue(hidden.editable());
            assertEquals(TestEnum.B, hidden.value());
            assertThrows(IllegalArgumentException.class, () -> enumValue.optionVisibleWhen("c", () -> true));
        } finally {
            ErrorHandler.unregister(enumValue);
        }

        AtomicReference<Integer> external = new AtomicReference<>(7);
        ProviderSelectionValue<Integer> provider = new ProviderSelectionValue<>(
                "typed_provider", external::get, external::set,
                () -> List.of(7, 9), String::valueOf, value -> "P" + value);
        try {
            provider.optionVisibleWhen("9", () -> false);
            List<Selection.Option<Integer>> options = provider.options();
            assertEquals(7, options.get(0).value());
            assertEquals(9, options.get(1).value());
            assertFalse(options.get(1).visible());
            assertThrows(IllegalArgumentException.class, () -> provider.optionVisibleWhen(" ", () -> true));
        } finally {
            ErrorHandler.unregister(provider);
        }

        ModeValue broken = new ModeValue("broken_visibility", "a", "a", "b");
        try {
            broken.optionVisibleWhen("b", () -> {
                throw new IllegalStateException("visibility predicate down");
            });
            Selection.Option<String> option = broken.options().stream()
                    .filter(o -> o.id().equals("b")).findFirst().orElseThrow();
            assertFalse(option.visible(), "visibility failure must fail closed");
            assertNotNull(ErrorHandler.failure(broken), "visibility failure must be reported as an incident");
            MutationResult blocked = broken.select("b");
            assertEquals(MutationResult.Outcome.PROHIBITED, blocked.outcome(),
                    "an unevaluable visibility rule must block interactive selection");
            assertNotNull(blocked.reason());
            assertEquals("a", broken.get());
        } finally {
            ErrorHandler.unregister(broken);
        }
    }

    @Test
    void allPr32ReasonCodesHaveEnAndRuTranslations() throws Exception {
        List<String> requiredCodes = List.of(
                "value.option_unavailable",
                "value.invalid_member",
                "bind.owned_by_another",
                "target_filters.fixed_players",
                "module.transition_off_thread",
                "module.transition_reentrant",
                "module.enable_vetoed",
                "module.disable_vetoed",
                "module.enable_failed",
                "module.disable_cleanup_failed",
                "module.lifecycle_failed",
                "module.transition_failed",
                "module.runtime_unavailable"
        );
        for (String lang : List.of("en_us.json", "ru_ru.json")) {
            java.nio.file.Path path = java.nio.file.Path.of(
                    "src/main/resources/assets/combatant/lang", lang);
            String json = java.nio.file.Files.readString(path);
            for (String code : requiredCodes) {
                assertTrue(json.contains("\"" + code + "\""), "Missing " + code + " in " + lang);
            }
        }
    }
}
