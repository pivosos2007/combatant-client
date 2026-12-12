/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.RuntimeGate;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Canonical runtime-gated module lookup contract.
 * Ordinary modules are visible only when {@link RuntimeGate#canRunModules()} is true;
 * {@link RuntimeControlModule} instances remain reachable during soft panic until runtime shutdown.
 */
public enum Modules {
    ;

    public static Module get(String id) {
        return ModuleManager.findById(id);
    }

    public static <T extends Module> T get(Class<T> type) {
        return ModuleManager.findByType(type);
    }

    public static <T extends Module> T require(Class<T> type) {
        T module = get(type);
        if (module != null) return module;
        if (!RuntimeGate.canRunModules()) {
            throw new IllegalStateException("Modules are not available while runtime state is " + ClientRuntime.state());
        }
        String typeName = type == null ? "<null>" : type.getName();
        throw new NoSuchElementException("Module is not registered: " + typeName);
    }

    public static <T extends Module> boolean enabled(Class<T> type) {
        T module = get(type);
        return module != null && module.isEnabled();
    }

    public static boolean enabled(String id) {
        Module module = get(id);
        return module != null && module.isEnabled();
    }

    public static List<Module> all() {
        return ModuleManager.getModules();
    }
}
