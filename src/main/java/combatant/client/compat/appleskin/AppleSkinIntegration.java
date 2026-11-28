/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import combatant.client.config.subsystem.AppleSkinConfig;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeState;
import squeek.appleskin.ModConfig;

public final class AppleSkinIntegration {
    private AppleSkinIntegration() { }

    public static boolean isEnabled() {
        return permitsDisplay(ClientRuntime.state()) && AppleSkinConfig.get().enabled();
    }

    static boolean permitsDisplay(ClientRuntimeState state) {
        return state == ClientRuntimeState.ACTIVE;
    }

    public static boolean showVanillaHud() {
        return isEnabled() && AppleSkinConfig.get().vanillaHud();
    }

    public static boolean showDebugInfo() {
        return isEnabled() && AppleSkinConfig.get().debugInfo();
    }

    public static void syncConfig() {
        if (ModConfig.INSTANCE != null) AppleSkinConfig.get().applyTo(ModConfig.INSTANCE);
    }
}
