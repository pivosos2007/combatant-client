/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.model.SettingFailure;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.module.Module;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureRegistry.Failure;
import combatant.client.runtime.error.FailureRegistry.Scope;
import combatant.client.runtime.error.FailureRegistry.State;
import net.minecraft.client.Minecraft;

import java.util.function.Supplier;

/**
 * Presentation-boundary failure isolation for setting rows. Model incidents stay
 * keyed by ConfigValue; widget incidents use the widget instance as their key and
 * never quarantine the model value.
 */
public final class SettingIsolation {
    private SettingIsolation() { }

    public static Object settingKey(Setting setting) {
        if (setting == null) return null;
        return setting.getConfigValue() != null ? setting.getConfigValue() : setting;
    }

    /** True when either the model value or this presentation widget is blocked. */
    public static boolean settingBlocked(Setting setting) {
        return ErrorHandler.blocked(settingKey(setting)) || ErrorHandler.blocked(setting);
    }

    /** Model failure when present, otherwise the presentation failure for this widget. */
    public static Failure settingFailure(Setting setting) {
        Failure model = ErrorHandler.failure(settingKey(setting));
        return model != null ? model : ErrorHandler.failure(setting);
    }

    public static void reportSetting(Setting setting, String phase, Throwable cause) {
        if (setting == null) throw FailureBoundary.propagate(cause);
        ErrorHandler.report(setting, Scope.SETTING,
                setting.getParent() instanceof Module module ? module.name() : "settings",
                setting.getName(), phase, cause, FailureBoundary.ISOLATE);
        ErrorHandler.quarantine(setting);
    }

    public static boolean runSetting(Setting setting, String phase, Runnable action) {
        if (!ErrorHandler.canRun(settingKey(setting)) || !ErrorHandler.canRun(setting)) return false;
        try {
            action.run();
            return true;
        } catch (RuntimeException e) {
            reportSetting(setting, phase, e);
            return false;
        }
    }

    public static <T> T callSetting(Setting setting, String phase, Supplier<T> action, T fallback) {
        if (!ErrorHandler.canRun(settingKey(setting)) || !ErrorHandler.canRun(setting)) return fallback;
        try {
            return action.get();
        } catch (RuntimeException e) {
            reportSetting(setting, phase, e);
            return fallback;
        }
    }

    public static boolean retrySetting(Setting setting) {
        Minecraft mc = Minecraft.getInstance();
        if (setting == null || mc == null || !mc.isSameThread()) return false;
        ConfigValue<?> value = setting.getConfigValue();
        Failure modelFailure = value == null ? null : ErrorHandler.failure(value);
        if (value != null && modelFailure != null && modelFailure.state() == State.QUARANTINED) {
            return SettingFailure.retry(value, value::verifyRecovery);
        }
        Object key = setting;
        Failure failure = ErrorHandler.failure(key);
        if (failure == null || failure.state() != State.QUARANTINED) return false;
        if (ErrorHandler.beginRecovery(key) == null) return false;
        try (AutoCloseable scope = ErrorHandler.recoveryScope(key)) {
            if (!setting.revalidatePresentation()) {
                Failure current = ErrorHandler.failure(key);
                if (current != null && current.state() == State.RECOVERING) ErrorHandler.recoveryFailed(key);
                return false;
            }
            return ErrorHandler.recovered(key);
        } catch (RuntimeException e) {
            reportSetting(setting, "recovery", e);
            return false;
        } catch (Exception e) {
            throw new IllegalStateException("Could not close recovery transaction", e);
        }
    }
}
