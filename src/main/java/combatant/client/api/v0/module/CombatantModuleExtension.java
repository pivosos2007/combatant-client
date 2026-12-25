/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.api.v0.module;

import combatant.client.features.module.Module;

/** Defines hooks around module registration, unregistration, lifecycle, ticking and frame updates. */
public interface CombatantModuleExtension {
    default void onRegister(ModuleExtensionContext context) {
    }

    /** Releases callbacks, listeners and other resources registered by {@link #onRegister}. */
    default void onUnregister(ModuleExtensionContext context) {
    }

    default boolean beforeEnable(Module module) {
        return true;
    }

    default void afterEnable(Module module) {
    }

    default boolean beforeDisable(Module module) {
        return true;
    }

    default void afterDisable(Module module) {
    }

    default boolean beforeTick(Module module) {
        return true;
    }

    default void afterTick(Module module) {
    }

    default boolean beforeFrame(Module module, float frameDeltaTicks) {
        return true;
    }

    default void afterFrame(Module module, float frameDeltaTicks) {
    }

}
