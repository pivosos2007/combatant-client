/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.model;

import combatant.client.config.SettingOwner;
import combatant.client.config.values.ConfigValue;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureRegistry.Failure;
import combatant.client.runtime.error.FailureRegistry.Scope;
import combatant.client.runtime.error.FailureRegistry.State;
import java.util.function.Supplier;

/**
 * Failure reporting for model values, keyed by value identity rather than by a GUI wrapper.
 */
public final class SettingFailure {

    private SettingFailure() { }

    /** Reports a value failure, quarantines the value for recovery, and returns the incident id. */
    public static String report(ConfigValue<?> value, String phase, Throwable cause) {
        Failure failure = ErrorHandler.report(value, Scope.SETTING, ownerName(value), value.getName(),
                phase, cause, FailureBoundary.ISOLATE);
        if (failure != null && failure.state() == State.FAILED) {
            ErrorHandler.quarantine(value);
        }
        return failure == null ? null : "F" + failure.id();
    }

    public static boolean canRun(ConfigValue<?> value) {
        return ErrorHandler.canRun(value);
    }

    public static String incidentId(ConfigValue<?> value) {
        if (value == null) return null;
        Failure failure = ErrorHandler.failure(value);
        return failure == null ? null : "F" + failure.id();
    }

    public static void unregister(ConfigValue<?> value) {
        if (value != null) {
            ErrorHandler.unregister(value);
        }
    }

    public static SettingStatus.Health health(ConfigValue<?> value) {
        Failure failure = ErrorHandler.failure(value);
        if (failure == null) return SettingStatus.Health.OPERATIONAL;
        return switch (failure.state()) {
            case HEALTHY -> SettingStatus.Health.OPERATIONAL;
            case FAILED -> SettingStatus.Health.FAILED;
            case QUARANTINED -> SettingStatus.Health.QUARANTINED;
            case RECOVERING -> SettingStatus.Health.RECOVERING;
        };
    }

    public static Reason healthReason(ConfigValue<?> value) {
        Failure failure = ErrorHandler.failure(value);
        if (failure == null || failure.state() == State.HEALTHY) return null;
        return Reason.of("value.unhealthy", failure.phase(), failure.summary());
    }

    /**
     * Canonical model recovery: re-runs the original operation inside a recovery transaction.
     * The incident is cleared only when {@code originalOperation} returns true without throwing
     * and without recording a new incident. A typed business refusal (for example a restriction
     * returning PROHIBITED through {@code mutate}) does not throw and does not itself record an
     * incident, so a probe may report it as healthy; refusals never quarantine the value.
     */
    public static boolean retry(ConfigValue<?> value) {
        return value != null && retry(value, value::verifyRecovery);
    }

    public static boolean retry(ConfigValue<?> value, Supplier<Boolean> originalOperation) {
        if (value == null || originalOperation == null) return false;
        if (ErrorHandler.beginRecovery(value) == null) return false;
        try (AutoCloseable scope = ErrorHandler.recoveryScope(value)) {
            boolean ok;
            try {
                ok = Boolean.TRUE.equals(originalOperation.get());
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                report(value, "recovery", ex);
                ok = false;
            }
            Failure current = ErrorHandler.failure(value);
            if (current != null && current.state() == State.FAILED) {
                ErrorHandler.quarantine(value);
                return false;
            }
            if (!ok || current == null || current.state() != State.RECOVERING) {
                if (current != null && current.state() == State.RECOVERING) ErrorHandler.recoveryFailed(value);
                return false;
            }
            return ErrorHandler.recovered(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not close recovery transaction", ex);
        }
    }

    private static String ownerName(ConfigValue<?> value) {
        SettingOwner owner = value.owner();
        String name = owner == null ? null : owner.name();
        return name == null || name.isBlank() ? "settings" : name;
    }
}
