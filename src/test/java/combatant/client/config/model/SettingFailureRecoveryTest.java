package combatant.client.config.model;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.runtime.error.FailureRegistry;
import combatant.client.runtime.error.FailureRegistry.State;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingFailureRecoveryTest {

    private static ConfigValue<String> brokenValue(String name, AtomicBoolean broken,
                                                      AtomicInteger normalizeCalls) {
        return new ConfigValue<String>(name, "ok") {
            @Override
            protected String normalizeValue(String candidate) {
                normalizeCalls.incrementAndGet();
                if ("bad".equals(candidate)) throw new IllegalArgumentException("bad input");
                return super.normalizeValue(candidate);
            }

            @Override
            protected void writeValue(String next) {
                if (broken.get()) throw new IllegalStateException("sink broken");
                super.writeValue(next);
            }

            @Override public Object toJson() { return get(); }

            @Override public LoadResult fromJson(Object json) {
                return json instanceof String s ? applyLoaded(s) : LoadResult.ignored();
            }
        };
    }

    @Test
    void retryRerunsOriginalOperationAndStaysQuarantinedWhileItKeepsThrowing() {
        AtomicBoolean broken = new AtomicBoolean(true);
        ConfigValue<String> value = brokenValue("retry_flag", broken, new AtomicInteger());
        try {
            SettingFailure.report(value, "write", new IllegalStateException("boom"));
            ErrorHandler.quarantine(value);

            Supplier<Boolean> originalOp = () -> {
                if (broken.get()) throw new IllegalStateException("still broken");
                return value.set("fixed").outcome() == MutationResult.Outcome.APPLIED;
            };

            assertFalse(SettingFailure.retry(value, originalOp));
            assertEquals(State.QUARANTINED, ErrorHandler.failure(value).state());
            assertEquals("ok", value.get());

            broken.set(false);
            assertTrue(SettingFailure.retry(value, originalOp));
            assertEquals("fixed", value.get());
            assertEquals(SettingStatus.Health.OPERATIONAL, SettingFailure.health(value));
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void businessRefusalDoesNotQuarantineAndRetryProbeMayReportRefusalAsHealthy() {
        AtomicBoolean broken = new AtomicBoolean(false);
        AtomicBoolean blocked = new AtomicBoolean(true);
        ConfigValue<String> value = brokenValue("biz_flag", broken, new AtomicInteger());
        value.editableWhen(blocked::get, Reason.of("value.restricted", "biz_flag"));
        try {
            MutationResult refused = value.set("x");
            assertEquals(MutationResult.Outcome.PROHIBITED, refused.outcome());
            assertNull(ErrorHandler.failure(value));

            blocked.set(false);
            broken.set(true);
            assertEquals(MutationResult.Outcome.FAILED, value.set("y").outcome());
            ErrorHandler.quarantine(value);

            broken.set(false);
            blocked.set(true);
            Supplier<Boolean> probe = () -> value.set("z").outcome() != MutationResult.Outcome.FAILED;
            assertTrue(SettingFailure.retry(value, probe));
            assertEquals(SettingStatus.Health.OPERATIONAL, SettingFailure.health(value));
            assertEquals("ok", value.get());
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void quarantinedLoadRefusesBeforeNormalizeRuns() {
        AtomicInteger normalizeCalls = new AtomicInteger();
        ConfigValue<String> value = brokenValue("load_flag", new AtomicBoolean(false), normalizeCalls);
        try {
            SettingFailure.report(value, "write", new IllegalStateException("boom"));
            ErrorHandler.quarantine(value);

            LoadResult loaded = value.fromJson("bad");
            assertEquals(LoadResult.Status.FAILED, loaded.status());
            assertEquals(0, normalizeCalls.get());
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void modelReportAutoQuarantinesAndVerifyRecoveryRequiresRealPredicateHeal() {
        AtomicBoolean throwing = new AtomicBoolean(true);
        BooleanValue value = new BooleanValue("auto_q", false)
                .editableWhen(() -> {
                    if (throwing.get()) throw new IllegalStateException("predicate down");
                    return false;
                }, Reason.of("value.restricted", "auto_q"));
        try {
            SettingFailure.report(value, "restriction", new IllegalStateException("predicate down"));
            assertEquals(SettingStatus.Health.QUARANTINED, SettingFailure.health(value));
            assertEquals(FailureRegistry.Scope.SETTING, ErrorHandler.failure(value).scope());
            assertNotNull(FailureIsolation.modelSettingFailure(() -> java.util.List.of(value)));

            assertFalse(SettingFailure.retry(value));
            assertEquals(SettingStatus.Health.QUARANTINED, SettingFailure.health(value));

            throwing.set(false);
            assertTrue(SettingFailure.retry(value));
            assertEquals(SettingStatus.Health.OPERATIONAL, SettingFailure.health(value));
        } finally {
            ErrorHandler.unregister(value);
        }
    }
}
