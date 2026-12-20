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
import combatant.client.config.model.SettingFailure;
import combatant.client.config.model.SettingStatus;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigValueFailureContractTest {

    @Test
    void separatesValidationInvalidFromUnexpectedNormalizeAndWriteFailures() {
        ConfigValue<String> value = new ConfigValue<>("contract", "ok") {
            @Override
            protected String normalizeValue(String candidate) {
                if ("invalid".equals(candidate)) throw new IllegalArgumentException("bad input");
                if ("crash_norm".equals(candidate)) throw new IllegalStateException("bug in normalize");
                if ("fatal_error".equals(candidate)) throw new AssertionError("fatal error");
                return super.normalizeValue(candidate);
            }

            @Override
            protected void writeValue(String next) {
                if ("crash_write".equals(next)) throw new IllegalStateException("bug in sink");
                super.writeValue(next);
                if ("crash_write_after".equals(next)) throw new IllegalStateException("bug after sink");
            }

            @Override public Object toJson() { return get(); }
            @Override public LoadResult fromJson(Object json) {
                return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
            }
        };

        try {
            // Validation error -> INVALID, stateChanged=false, no failure incident
            MutationResult invalid = value.set("invalid");
            assertEquals(MutationResult.Outcome.INVALID, invalid.outcome());
            assertFalse(invalid.stateChanged());
            assertNull(ErrorHandler.failure(value));

            // Unexpected normalize exception -> FAILED, stateChanged=false, incident reported
            MutationResult normFail = value.set("crash_norm");
            assertEquals(MutationResult.Outcome.FAILED, normFail.outcome());
            assertFalse(normFail.stateChanged());
            assertNotNull(normFail.incidentId());
            assertNotNull(ErrorHandler.failure(value));
            // A normalize failure has no replayable candidate; default recovery must not clear it falsely.
            assertFalse(SettingFailure.retry(value));
            assertEquals(SettingStatus.Health.QUARANTINED, SettingFailure.health(value));
            ErrorHandler.unregister(value);

            // Write failure before mutating state -> FAILED, stateChanged=false, incident reported
            MutationResult writeFail = value.set("crash_write");
            assertEquals(MutationResult.Outcome.FAILED, writeFail.outcome());
            assertFalse(writeFail.stateChanged());
            assertNotNull(writeFail.incidentId());
            ErrorHandler.unregister(value);

            // Write failure after mutating state -> FAILED, stateChanged=true, incident reported
            MutationResult writeAfterFail = value.set("crash_write_after");
            assertEquals(MutationResult.Outcome.FAILED, writeAfterFail.outcome());
            assertTrue(writeAfterFail.stateChanged());
            assertNotNull(writeAfterFail.incidentId());
            ErrorHandler.unregister(value);

            // Fatal Error propagates untouched
            assertThrows(AssertionError.class, () -> value.set("fatal_error"));
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void optionalObserverFailureDoesNotDetachAndRequiredObserverFailureReturnsFailedAfterMutation() {
        StringValue value = new StringValue("obs_test", "a");
        AtomicInteger optionalCalls = new AtomicInteger();

        try {
            value.subscribe(rev -> {
                optionalCalls.incrementAndGet();
                throw new IllegalStateException("optional boom");
            }, ConfigValue.ObserverPolicy.OPTIONAL);

            MutationResult first = value.set("b");
            assertEquals(MutationResult.Outcome.APPLIED, first.outcome());
            assertTrue(first.stateChanged());
            assertEquals(1, optionalCalls.get());
            assertNotNull(ErrorHandler.failure(value));
            ErrorHandler.unregister(value);

            // Optional observer was NOT silently detached -> called again on second change
            MutationResult second = value.set("c");
            assertEquals(MutationResult.Outcome.APPLIED, second.outcome());
            assertEquals(2, optionalCalls.get());
            ErrorHandler.unregister(value);

            // Required observer failure -> FAILED with stateChanged=true
            value.subscribeRequired(rev -> {
                throw new IllegalStateException("required invariant broken");
            });
            MutationResult third = value.set("d");
            assertEquals(MutationResult.Outcome.FAILED, third.outcome());
            assertTrue(third.stateChanged());
            assertEquals("value.observer_failed", third.reason().code());
            assertNotNull(third.incidentId());
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void loadResultFailedUsesStatusFailedNotInvalid() {
        LoadResult before = LoadResult.failed(Reason.of("value.failed", "x", "F1"), "F1");
        assertEquals(LoadResult.Status.FAILED, before.status());
        assertFalse(before.stateChanged());
        assertFalse(before.changed());

        LoadResult after = LoadResult.failedAfterMutation(Reason.of("value.observer_failed", "x", "F2"), "F2");
        assertEquals(LoadResult.Status.FAILED, after.status());
        assertTrue(after.stateChanged());
        assertTrue(after.changed());
    }
}
