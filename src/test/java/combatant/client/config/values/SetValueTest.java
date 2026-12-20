/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SetValueTest {
    private static Set<String> ordered(String... entries) {
        return new LinkedHashSet<>(Arrays.asList(entries));
    }

    @Test void constructorAndSetterDetachSnapshotsAndPreserveExactStrings() {
        var defaults = ordered(" Mixed Case ", "", "  ", null, "mixed case");
        var model = new SetValue("text", defaults);
        var initial = model.get();
        defaults.clear();
        assertEquals(List.of(" Mixed Case ", "", "  ", "mixed case"), List.copyOf(initial));
        assertThrows(UnsupportedOperationException.class, () -> initial.add("injected"));
        assertEquals(0L, model.revision());

        var replacement = ordered("b", "a");
        model.set(replacement);
        replacement.clear();
        assertEquals(List.of("b", "a"), List.copyOf(model.get()));
        assertEquals(List.of(" Mixed Case ", "", "  ", "mixed case"), List.copyOf(initial));
        var iterator = model.get().iterator();
        iterator.next();
        assertThrows(UnsupportedOperationException.class, iterator::remove);
        assertEquals(1L, model.revision());
    }

    @Test void pureReorderPublishesOnceAndIdenticalReplacementPreservesIdentity() throws Exception {
        var model = new SetValue("text", ordered("a", "b"));
        var original = model.get();
        var observed = new ArrayList<List<String>>();
        var revisions = new ArrayList<Long>();
        try (var listener = model.subscribe(rev -> {
            observed.add(List.copyOf(model.get()));
            revisions.add(rev);
        })) {
            model.set(ordered("a", "b"));
            model.set(original);
            assertSame(original, model.get());
            assertEquals(0L, model.revision());
            model.set(ordered("b", "a"));
            var reordered = model.get();
            assertNotSame(original, reordered);
            assertEquals(List.of("a", "b"), List.copyOf(original));
            assertEquals(List.of("b", "a"), List.copyOf(reordered));
            model.set(ordered("b", "a"));
            assertSame(reordered, model.get());
            assertEquals(List.of(List.of("b", "a")), observed);
            assertEquals(List.of(1L), revisions);
        }
    }

    @Test void membershipMutationsPublishOnlyOnActualChanges() throws Exception {
        var model = new SetValue("text", ordered("a", "b"));
        var observed = new ArrayList<List<String>>();
        try (var listener = model.subscribe(rev -> observed.add(List.copyOf(model.get())))) {
            assertFalse(model.addEntry("a"));
            assertFalse(model.addEntry(null));
            assertFalse(model.removeEntry("missing"));
            assertFalse(model.removeEntry(null));
            assertTrue(model.addEntry("c"));
            assertTrue(model.removeEntry("b"));
            assertTrue(model.addEntry("b"));
            assertEquals(List.of("a", "c", "b"), List.copyOf(model.get()));
            assertEquals(List.of(List.of("a", "b", "c"), List.of("a", "c"), List.of("a", "c", "b")), observed);
            assertEquals(3L, model.revision());
        }
    }

    @Test void deserializationPublishesOneOrderedReplacementAndRejectsMalformedEntries() throws Exception {
        var model = new SetValue("text", ordered("a", "b"));
        var observed = new ArrayList<List<String>>();
        try (var listener = model.subscribe(rev -> observed.add(List.copyOf(model.get())))) {
            model.fromJson(Map.of("a", true));
            model.fromJson(null);
            assertEquals(0L, model.revision());
            assertEquals(LoadResult.Status.INVALID,
                    model.fromJson(Arrays.asList("b", 17, "a", null, "b")).status());
            assertEquals(List.of("a", "b"), List.copyOf(model.get()));
            assertEquals(0L, model.revision());
            assertEquals(LoadResult.Status.APPLIED,
                    model.fromJson(Arrays.asList("b", "a", "b")).status());
            assertEquals(List.of("b", "a"), List.copyOf(model.get()));
            assertEquals(List.of("b", "a"), model.toJson());
            var current = model.get();
            model.fromJson(List.of("b", "a"));
            assertSame(current, model.get());
            assertEquals(List.of(List.of("b", "a")), observed);
            assertEquals(1L, model.revision());
        }
    }

    @Test void writeFailureIsRecoveredOnlyByReplayingTheFailedWrite() {
        var fail = new java.util.concurrent.atomic.AtomicBoolean(true);
        var failing = new SetValue("failing", ordered("a")) {
            @Override
            protected void writeValue(Set<String> next) {
                if (fail.get()) throw new IllegalStateException("sink down");
                super.writeValue(next);
            }
        };
        try {
            MutationResult result = failing.set(ordered("b"));
            assertEquals(MutationResult.Outcome.FAILED, result.outcome());
            assertNotNull(result.incidentId());
            assertFalse(result.stateChanged());
            assertEquals(MutationResult.Outcome.PROHIBITED, failing.set(ordered("c")).outcome());
            assertEquals(List.of("a"), List.copyOf(failing.get()));

            assertFalse(combatant.client.config.model.SettingFailure.retry(failing));
            assertEquals(combatant.client.config.model.SettingStatus.Health.QUARANTINED,
                    combatant.client.config.model.SettingFailure.health(failing));

            fail.set(false);
            assertTrue(combatant.client.config.model.SettingFailure.retry(failing));
            assertEquals(List.of("b"), List.copyOf(failing.get()));
            assertEquals(combatant.client.config.model.SettingStatus.Health.OPERATIONAL,
                    combatant.client.config.model.SettingFailure.health(failing));
        } finally {
            ErrorHandler.unregister(failing);
        }

        var observed = new SetValue("observed", ordered("a"));
        observed.subscribeRequired(rev -> {
            throw new IllegalStateException("required down");
        });
        try {
            MutationResult result = observed.set(ordered("b"));
            assertEquals(MutationResult.Outcome.FAILED, result.outcome());
            assertTrue(result.stateChanged());
            assertEquals("value.observer_failed", result.reason().code());
            assertEquals(1L, observed.revision());
        } finally {
            ErrorHandler.unregister(observed);
        }
    }

    @Test void clearAndNullDefaultsKeepStableEmptySnapshot() {
        var model = new SetValue("text", null);
        assertTrue(model.get().isEmpty());
        var initial = model.get();
        model.set(null);
        model.fromJson(List.of());
        assertSame(initial, model.get());
        assertEquals(0L, model.revision());
        model.set(ordered("a", "b"));
        model.set(Set.of());
        var empty = model.get();
        model.set(null);
        assertSame(empty, model.get());
        assertEquals(2L, model.revision());
    }

    @Test void externalAdaptersCannotUseNativeMembershipAuthority() {
        var nativeModel = new SetValue("native");
        var external = new SetValue("external") { };
        assertTrue(nativeModel.supportsAtomicUiEdits());
        assertFalse(external.supportsAtomicUiEdits());
        assertThrows(UnsupportedOperationException.class, () -> external.addEntry("a"));
        assertThrows(UnsupportedOperationException.class, () -> external.removeEntry("a"));
        assertEquals(0L, external.revision());
    }
}
