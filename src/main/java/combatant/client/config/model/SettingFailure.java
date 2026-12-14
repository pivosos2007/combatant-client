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

/**
 * Failure reporting for model values, keyed by value identity rather than by a GUI wrapper.
 */
public final class SettingFailure {

    private SettingFailure() { }

    /** Reports a value failure and returns the incident id, or null when no incident was recorded. */
    public static String report(ConfigValue<?> value, String phase, Throwable cause) {
        Failure failure = ErrorHandler.report(value, Scope.SETTING, ownerName(value), value.getName(),
                phase, cause, FailureBoundary.ISOLATE);
        return failure == null ? null : "F" + failure.id();
    }

    public static boolean canRun(ConfigValue<?> value) {
        return ErrorHandler.canRun(value);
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

    /** Re-decodes the stored value. The incident is cleared only when that decode succeeds. */
    public static boolean retry(ConfigValue<?> value) {
        if (value == null || ErrorHandler.beginRecovery(value) == null) return false;
        try (AutoCloseable scope = ErrorHandler.recoveryScope(value)) {
            LoadResult loaded = value.fromJson(value.toJson());
            SettingStatus status = value.status();
            boolean ok = loaded.status() != LoadResult.Status.INVALID
                    && loaded.status() != LoadResult.Status.FAILED
                    && (status.health() == SettingStatus.Health.OPERATIONAL
                        || ErrorHandler.isRecovering(value));
            if (!ok) {
                Failure current = ErrorHandler.failure(value);
                if (current != null && current.state() == State.RECOVERING) ErrorHandler.recoveryFailed(value);
                return false;
            }
            return ErrorHandler.recovered(value);
        } catch (RuntimeException ex) {
            report(value, "recovery", ex);
            return false;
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
