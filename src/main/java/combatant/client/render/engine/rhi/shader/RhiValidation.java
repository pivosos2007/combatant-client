/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import combatant.client.util.logging.DebugLog;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Selects optional RHI diagnostics. Disabling these checks does not disable the mandatory
 * argument and capability validation performed by individual resource operations.
 * The switch is evaluated on demand rather than fixed at resource creation.
 */
public final class RhiValidation {
    private RhiValidation() {}

    /**
     * @return whether the {@code combatant.rhi.validation} system property is true,
     *         Fabric reports a development environment, or diagnostic logging is enabled
     */
    public static boolean enabled() {
        return Boolean.getBoolean("combatant.rhi.validation")
                || FabricLoader.getInstance().isDevelopmentEnvironment()
                || DebugLog.isEnabled();
    }

    /**
     * Reports a repeated close detected by the resource owner. This method neither destroys
     * the resource nor checks its native state. With optional validation disabled it returns
     * normally, allowing the caller to skip the repeated close.
     *
     * @param resourceKind diagnostic resource category
     * @param label diagnostic resource label
     * @throws IllegalStateException if optional validation is enabled
     */
    public static void doubleDestroy(String resourceKind, String label) {
        if (enabled()) {
            throw new IllegalStateException("Double destroy of " + resourceKind + ": " + label);
        }
    }
}
