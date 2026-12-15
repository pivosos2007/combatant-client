/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.MutationResult;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SelectionContractTest {

    @Test
    void flagSetBulkSetReturnsProhibitedAndGetIsUnmodifiable() {
        TargetFilterValue filters = new TargetFilterValue("targets", Map.of(), true);

        assertThrows(UnsupportedOperationException.class, () -> filters.get().put("unknown", true));
        assertThrows(UnsupportedOperationException.class, () -> filters.get().clear());

        // Single-member edit of fixed PLAYERS_ONLY is PROHIBITED
        MutationResult single = filters.set(TargetFilterFlag.PLAYERS_ONLY, false);
        assertEquals(MutationResult.Outcome.PROHIBITED, single.outcome());

        // Whole-map bulk edit must return the same PROHIBITED outcome (not INVALID) and leave state untouched
        Map<String, Boolean> bulkAttempt = filters.snapshotById();
        bulkAttempt.put(TargetFilterFlag.PLAYERS_ONLY.settingId(), false);
        MutationResult bulk = filters.set(bulkAttempt);
        assertEquals(MutationResult.Outcome.PROHIBITED, bulk.outcome());
        assertEquals(single.reason(), bulk.reason());
        assertTrue(filters.get(TargetFilterFlag.PLAYERS_ONLY));

        // Unknown interactive member ID is rejected
        Map<String, Boolean> unknownAttempt = filters.snapshotById();
        unknownAttempt.put("nonexistent_flag", true);
        assertEquals(MutationResult.Outcome.INVALID, filters.set(unknownAttempt).outcome());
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

            // Throwing dynamic provider -> FAILED with incident
            explode.set(true);
            MutationResult failed = mode.set("light");
            assertEquals(MutationResult.Outcome.FAILED, failed.outcome());
            assertEquals("dark", mode.get());
            ErrorHandler.unregister(mode);

            // Once option becomes available, interactive set succeeds
            explode.set(false);
            options.set(List.of("dark", "light"));
            assertEquals(MutationResult.Outcome.APPLIED, mode.set("light").outcome());
            assertEquals("light", mode.get());
        } finally {
            ErrorHandler.unregister(mode);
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

            // Throwing applier -> FAILED, external & internal state unchanged
            failApply.set(true);
            MutationResult failed = selection.set("beta");
            assertEquals(MutationResult.Outcome.FAILED, failed.outcome());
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
}
