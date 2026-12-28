/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.addon;

import combatant.client.api.v0.module.CombatantModuleExtension;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public enum ModuleExtensionManager {
    ;

    private static final Map<String, List<RegisteredExtension>> EXTENSIONS = new LinkedHashMap<>();
    /** Immutable snapshots per normalized module id so hook dispatch never copies live extension lists. */
    private static volatile Map<String, List<RegisteredExtension>> snapshots = Map.of();

    public static boolean register(String addonId, String moduleId, CombatantModuleExtension extension) {
        if (extension == null || moduleId == null || moduleId.isBlank()) return false;
        Module module = ModuleManager.get(moduleId);
        if (module == null) {
            DebugLog.warn("[Addons] Module extension target missing: addon=%s module=%s", addonId, moduleId);
            return false;
        }
        String normalized = normalize(moduleId);
        ModuleExtensionContextImpl context = new ModuleExtensionContextImpl(addonId, module);
        try {
            extension.onRegister(context);
        } catch (Throwable t) {
            try {
                context.rollback();
            } catch (Throwable cleanupFailure) {
                t.addSuppressed(cleanupFailure);
            }
            FailureBoundary.requireRecoverable(t);
            DebugLog.error("[Addons] Module extension registration failed: %s", t, normalized);
            return false;
        }
        RegisteredExtension registered = new RegisteredExtension(addonId, extension, context);
        EXTENSIONS.computeIfAbsent(normalized, ignored -> new ArrayList<>()).add(registered);
        rebuildSnapshots();
        ModuleManager.refreshPhaseSubscriptions();
        return true;
    }

    /** Unregisters every extension owned by an addon and releases its extension settings/options. */
    public static int unregisterAddon(String addonId) {
        String normalizedAddon = normalize(addonId);
        if (normalizedAddon.isEmpty()) return 0;
        int removed = 0;
        var iterator = EXTENSIONS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            List<RegisteredExtension> list = entry.getValue();
            for (int i = list.size() - 1; i >= 0; i--) {
                RegisteredExtension registered = list.get(i);
                if (!registered.addonId().equals(normalizedAddon)) continue;
                list.remove(i);
                release(registered);
                removed++;
            }
            if (list.isEmpty()) iterator.remove();
        }
        if (removed > 0) {
            rebuildSnapshots();
            ModuleManager.refreshPhaseSubscriptions();
        }
        return removed;
    }

    /** Unregisters extensions bound to a module whose owner lifetime has ended. */
    public static int unregisterModule(Module module) {
        if (module == null) return 0;
        List<RegisteredExtension> list = EXTENSIONS.remove(normalize(module.name()));
        if (list == null || list.isEmpty()) return 0;
        for (int i = list.size() - 1; i >= 0; i--) {
            release(list.get(i));
        }
        rebuildSnapshots();
        ModuleManager.refreshPhaseSubscriptions();
        return list.size();
    }

    /** Whether any registered extension currently targets this module. */
    public static boolean hasExtensions(Module module) {
        if (module == null) return false;
        return snapshots.containsKey(normalize(module.name()));
    }

    private static void release(RegisteredExtension registered) {
        Throwable failure = null;
        try {
            registered.extension().onUnregister(registered.context());
        } catch (Throwable t) {
            failure = t;
        }
        try {
            registered.context().rollback();
        } catch (Throwable cleanupFailure) {
            if (failure == null) failure = cleanupFailure;
            else if (cleanupFailure != failure) failure.addSuppressed(cleanupFailure);
        }
        if (failure == null) return;
        FailureBoundary.requireRecoverable(failure);
        DebugLog.error("[Addons] Module extension cleanup failed: addon=%s module=%s",
                failure, registered.addonId(), registered.extension().getClass().getName());
    }

    public static int count() {
        int count = 0;
        for (List<RegisteredExtension> list : EXTENSIONS.values()) {
            count += list.size();
        }
        return count;
    }

    public static boolean beforeEnable(Module module) {
        return all("before_enable", module, extension -> extension.beforeEnable(module));
    }

    public static void afterEnable(Module module) {
        each("after_enable", module, extension -> extension.afterEnable(module));
    }

    public static boolean beforeDisable(Module module) {
        return all("before_disable", module, extension -> extension.beforeDisable(module));
    }

    public static void afterDisable(Module module) {
        each("after_disable", module, extension -> extension.afterDisable(module));
    }

    public static boolean beforeTick(Module module) {
        return all("before_tick", module, extension -> extension.beforeTick(module));
    }

    public static void afterTick(Module module) {
        each("after_tick", module, extension -> extension.afterTick(module));
    }

    public static boolean beforeFrame(Module module, float frameDeltaTicks) {
        return all("before_frame", module, extension -> extension.beforeFrame(module, frameDeltaTicks));
    }

    public static void afterFrame(Module module, float frameDeltaTicks) {
        each("after_frame", module, extension -> extension.afterFrame(module, frameDeltaTicks));
    }

    private static boolean all(String hook, Module module, ExtensionBooleanCall call) {
        List<RegisteredExtension> extensions = extensions(module);
        if (extensions.isEmpty()) return true;
        boolean proceed = true;

        for (RegisteredExtension registered : extensions) {
            if (!AddonManager.isActive(registered.addonId())) continue;
            try {
                proceed &= call.invoke(registered.extension());
            } catch (Throwable t) {
                DebugLog.error("[Addons] Module extension hook failed: addon=%s module=%s",
                        t, registered.addonId(), module == null ? "" : module.name());
            }
        }
        return proceed;
    }

    private static void each(String hook, Module module, ExtensionVoidCall call) {
        List<RegisteredExtension> extensions = extensions(module);
        if (extensions.isEmpty()) return;

        for (RegisteredExtension registered : extensions) {
            if (!AddonManager.isActive(registered.addonId())) continue;
            try {
                call.invoke(registered.extension());
            } catch (Throwable t) {
                DebugLog.error("[Addons] Module extension hook failed: addon=%s module=%s",
                        t, registered.addonId(), module == null ? "" : module.name());
            }
        }
    }



    private static List<RegisteredExtension> extensions(Module module) {
        if (module == null) return List.of();
        List<RegisteredExtension> list = snapshots.get(normalize(module.name()));
        return list == null ? List.of() : list;
    }

    private static void rebuildSnapshots() {
        Map<String, List<RegisteredExtension>> next = new LinkedHashMap<>();
        for (Map.Entry<String, List<RegisteredExtension>> entry : EXTENSIONS.entrySet()) {
            List<RegisteredExtension> list = entry.getValue();
            if (!list.isEmpty()) next.put(entry.getKey(), List.copyOf(list));
        }
        snapshots = Map.copyOf(next);
    }

    private static String normalize(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }

    @FunctionalInterface
    private interface ExtensionBooleanCall {
        boolean invoke(CombatantModuleExtension extension);
    }

    @FunctionalInterface
    private interface ExtensionVoidCall {
        void invoke(CombatantModuleExtension extension);
    }

    private record RegisteredExtension(String addonId, CombatantModuleExtension extension,
                                       ModuleExtensionContextImpl context) {
    }
}
