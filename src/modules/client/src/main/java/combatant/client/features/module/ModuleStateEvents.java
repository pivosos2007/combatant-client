/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Synchronous module-state observation and transition feedback policy. */
public final class ModuleStateEvents {
    private static final List<ModuleStateListener> listeners = new ArrayList<>();
    private static volatile ModuleStateListener[] listenerSnapshot = new ModuleStateListener[0];
    private static boolean suppressToggleSound;
    private static boolean suppressNotifications;

    private ModuleStateEvents() { }

    /** Each registration owns its own subscription, even if the same listener is registered twice. */
    public static AutoCloseable addListener(ModuleStateListener listener) {
        Objects.requireNonNull(listener);
        ModuleStateListener registration = listener::onModuleStateChanged;
        synchronized (listeners) {
            listeners.add(registration);
            listenerSnapshot = listeners.toArray(ModuleStateListener[]::new);
        }
        return () -> {
            synchronized (listeners) {
                if (listeners.remove(registration)) listenerSnapshot = listeners.toArray(ModuleStateListener[]::new);
            }
        };
    }

    public static void notifyChanged(Module module, boolean enabled) {
        if (suppressNotifications) return;
        ModuleStateListener[] snapshot = listenerSnapshot;
        for (int i = 0; i < snapshot.length; i++) {
            try {
                snapshot[i].onModuleStateChanged(module, enabled);
            } catch (RuntimeException e) {
                FailureBoundary.requireRecoverable(e);
                DebugLog.error("Module state listener failed: {}", e, module.name());
            }
        }
    }

    public static boolean isToggleSoundSuppressed() {
        return suppressToggleSound;
    }

    /** Runs one lifecycle transition without the ordinary module-toggle sound. */
    public static void runWithToggleSoundSuppressed(Runnable action) {
        if (action == null) return;
        boolean previous = suppressToggleSound;
        suppressToggleSound = true;
        try {
            action.run();
        } finally {
            suppressToggleSound = previous;
        }
    }

    public static boolean callWithToggleSoundSuppressed(BooleanSupplier action) {
        if (action == null) return false;
        boolean previous = suppressToggleSound;
        suppressToggleSound = true;
        try {
            return action.getAsBoolean();
        } finally {
            suppressToggleSound = previous;
        }
    }

    /** Runs a batch transition without module-state notifications. */
    public static void runWithoutNotifications(Runnable action) {
        if (action == null) return;
        boolean previous = suppressNotifications;
        suppressNotifications = true;
        try {
            action.run();
        } finally {
            suppressNotifications = previous;
        }
    }

    /** Runs config profile application without toggle sounds or module-state notifications. */
    public static void runSilentConfigApply(Runnable action) {
        if (action == null) return;
        boolean previousSound = suppressToggleSound;
        boolean previousNotifications = suppressNotifications;
        suppressToggleSound = true;
        suppressNotifications = true;
        try {
            action.run();
        } finally {
            suppressToggleSound = previousSound;
            suppressNotifications = previousNotifications;
        }
    }
}
